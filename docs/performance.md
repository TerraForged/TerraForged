# Manual performance checks

These checks are intentionally excluded from Gradle build/test tasks. No throughput or allocation improvement has yet been measured. Pool and cache fixes address demonstrated correctness defects; disabling unsafe recycling can increase allocations on cache misses.

Use Java 17 and one dedicated server at a time. Use identical heap sizes, processor limits, seed, world preset, mods, view distance and simulation distance for every comparison. Record the commit, loader versions, CPU, memory, JVM command line and server properties alongside results. Test clean disposable worlds, never existing player saves.

## Production settings

`Environment.hasFlag` tests property presence. Even `-Ddev=false` enables development behavior. Omit `dev`, `unlimited`, `debugging` and `profiling` JVM properties. Confirm startup logs show all four flags false. For Gradle launches, pass `-PterraforgedDev=false` to omit `-Ddev` (the default is true). Prefer installed release jars on a dedicated loader server for final measurements. Keep Minecraft's normal development mappings: the TerraForged flag is the relevant distinction.

Use fixed `-Xms` and `-Xmx` values and add `-Xlog:gc*,safepoint:file=/absolute/path/gc.log:time,uptime,level,tags` to the server JVM, not only the Gradle daemon. Avoid forcing GC during timed generation.

## Controlled workload

1. Boot a fresh TerraForged world with a recorded seed and wait for spawn preparation and `Done`. Save the startup log as a separate cold-start measurement.
2. Warm up by generating an untimed area outside spawn. With Chunky installed for both target loaders, use a square selection centered at block coordinates `4096 4096`, radius `128`, and run `chunky start`; wait for its completion message.
3. Start the recording below. Generate a square centered at `8192 8192`, radius `256`, using the same Chunky settings on every run. Record Chunky's actual completed chunk count and elapsed time; boundaries and preexisting chunks can change that count. Wait for completion before stopping the recording.
4. Save the world, unload the generated area, and let the server idle for a fixed two minutes. Capture a separate idle recording to inspect retained resources. Stop the server gracefully.
5. Repeat at least three times with fresh worlds. Report median and range for chunks/second, allocation rate, GC pause totals/maxima and post-GC live heap. Do not combine spawn-generation timing with warmed throughput. Compare loader results separately.

Chunky is an optional manual workload driver, not a production dependency. Record its version and verify that the TerraForged preset is active before interpreting results. A vanilla-preset control distinguishes general server cost from generator cost. For compatibility/performance comparisons, add one mod at a time and repeat identical settings.

## JFR

Find the actual server process with `jcmd -l`; do not select the Gradle daemon. From the repository root:

```sh
JAVA_HOME=/path/to/jdk17 bash tools/profile-server.sh SERVER_PID /absolute/path/terraforged.jfr
```

The script prints the JVM command line and starts a bounded recording. It does not drive chunks, stop the server, or alter a world. Stop recording after the workload:

```sh
/path/to/jdk17/bin/jcmd SERVER_PID JFR.stop name=terraforged
/path/to/jdk17/bin/jfr summary /absolute/path/terraforged.jfr
```

Inspect allocation samples by class and stack, GC pause events, thread parking and CPU samples in JDK Mission Control. Prioritize terrain arrays, erosion buffers, cache entries and future/task objects. JFR allocation sampling is approximate: do not present sampled object totals as exact bytes per chunk. Use the same recording configuration for all comparisons. Optional `jcmd SERVER_PID GC.class_histogram` can pause the server and trigger collection; run it only after timing, and label it separately.

## Current ownership constraints

Concurrent caches expose values without leases. Eviction does not establish that readers have finished, and future completion does not establish that dependent consumers have finished. Terrain arrays, river pieces and continent cells therefore cannot safely return to pools on eviction. Any future recycling optimization must first demonstrate exclusive ownership or implement leases, and must be checked under concurrent generation before benchmarking.

## Dependency-free RCON workload

`tools/check-world.py` uses Python's standard library and vanilla commands. Enable RCON on a disposable server and supply its password through `RCON_PASSWORD` (never commit it). Use port 25595 for the prepared Forge server and 25596 for Fabric. Run an 8×8 or 16×16 square at distant chunk coordinates; the world must have no existing forced chunks.

```sh
python3 tools/check-world.py --port 25595 --chunk-x 512 --chunk-z 512 --side 8
```

Each chunk requires a positive `execute if loaded` response. The helper has a deadline, saves and flushes after completion, removes its forced chunk selection, and optionally sends `stop` with `--stop`. JSON timing includes submission and polling overhead but excludes authentication, preflight and saving. It measures chunk availability, not isolated generation CPU time; use fresh coordinates/worlds and inspect the recording alongside the result. Do not compare these timings directly with Chunky timings. The optional stop command is sent only after success; check server logs/process exit separately.

## Saved-world inspection

After stopping a disposable server, run `python tools/inspect-world.py /path/to/world --hashes /path/to/hashes.json`. The standard-library reader reports chunk statuses, biome palette occurrences and structure starts in fully generated chunks. Palette occurrences are not biome volume or player population counts. Section hashes cover block states and biomes, excluding light arrays and time fields; comparing common coordinates before and after reload helps detect unintended terrain changes. Normal block updates can legitimately change hashes, so investigate differences rather than assuming corruption. Do not inspect region files while the server is writing them.

For an encoding-independent comparison, run `python tools/compare-worlds.py /path/to/before/region /path/to/after/region`. It decodes blocks and biomes for common full chunks and reports exact transitions. Compare stopped snapshots; it rejects missing inputs and a comparison with no common full chunks.

## Measured unbounded-cache baseline, 16 December 2026

Packaged Forge 47.3.0 on Minecraft 1.20.1, Java 17, `-Xms512M -Xmx2G -XX:ActiveProcessorCount=2`, with TerraForged development flags absent. This run includes the port and earlier correctness fixes but precedes the terrain-cache size bound; it is not a comparison against the historical mod. Seed `846731092`, view distance 4 and simulation distance 4 were held constant. One warmup area at chunk coordinates (256,256) preceded three fresh 8×8 selections. Each selection positively confirmed 64 loaded chunks. The helper includes polling overhead in elapsed time.

| Phase / chunk origin | Elapsed seconds | Chunks/second | Recorded GC events | Sum of GC pauses ms | Longest GC pause ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1 / (512,512) | 13.183 | 4.855 | 3 | 141.536 | 72.693 |
| 2 / (768,768) | 8.908 | 7.185 | 6 | 294.278 | 66.334 |
| 3 / (1024,1024) | 9.343 | 6.850 | 8 | 285.993 | 47.870 |

GC figures come from `jdk.GarbageCollection` events inside each phase recording. Recordings also cover command/save overhead around the timed workload. Histogram-triggered full collections occurred after recordings stopped and are excluded. All recorded events were G1 young collections; one phase-3 event was GCLocker initiated. This single sequential run has warmup and terrain variation and does not establish a throughput improvement.

Live histograms were taken after each workload, save/unforce, and 15 seconds of idle time. The histogram command requests collection and is outside timed generation.

| Snapshot | Retained CacheValue count | Retained TerrainData count | All live object bytes |
| --- | ---: | ---: | ---: |
| After warmup | 344 | 352 | 360,783,048 |
| After phase 1 | 472 | 480 | 372,767,168 |
| After phase 2 | 600 | 608 | 379,546,704 |
| After phase 3 | 728 | 737 | 387,418,152 |

The cache retains another 128 entries per distant selection. The source confirms that references/biomes create entries while only decoration drops them, leaving partially generated dependency halos in an unbounded map. TerrainData has four 256-element float arrays and one 256-element reference array: roughly 5 KiB of array payload per entry under compressed references, plus headers and holders. Whole-heap growth is not attributable solely to this cache. A 2,048-entry bound has been implemented for subsequent validation; this table does not validate that bound.

JFR allocation weights are not exact allocation counts. Phase 1 contained only 20 float-array samples, with five carrying weights near 0.7–1.1 GB. Starting recordings on already-running workers can bias attribution of preceding unsampled bytes. Consequently these samples do not establish gigabytes of erosion-array allocations or justify unsafe recycling. Use continuous recordings and thread-allocation deltas for any subsequent allocation-rate claim.

Raw local evidence: `/workspace/scratch/profiles/forge-unbounded-repeat/` contains `command.txt`, `warmup.json`, `results.json`, `heap-0.txt` through `heap-3.txt`, and `phase-1.jfr` through `phase-3.jfr`. Derived `gc-1.json` through `gc-3.json` were produced with `jfr print --json --events jdk.GarbageCollection`. These workspace artifacts are not checked into Git and may not survive workspace deletion. JFR includes JVM/environment metadata; review it before external sharing.

## Measured bounded-cache followup

The same packaged Forge settings, seed and first three selections were repeated with the 2,048-entry cache bound. The profiled Forge jar had SHA-256 `526eaae7db1712f92a75bf8dd1b77c01bdad910bd0e74f587ef8fde3ef5f5da8`. This artifact predates the subsequent erosion error-propagation cleanup; the measurements must not be presented as a profile of a later final artifact.

| Phase / chunk origin | Elapsed seconds | Chunks/second | Recorded GC events | Sum of GC pauses ms | Longest GC pause ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1 / (512,512) | 11.851 | 5.401 | 4 | 167.570 | 85.635 |
| 2 / (768,768) | 7.028 | 9.106 | 5 | 212.945 | 59.217 |
| 3 / (1024,1024) | 8.576 | 7.462 | 8 | 278.089 | 54.340 |

These are observations from one paired sequence, not evidence of a general speed improvement. In particular, the cache had not reached its bound during these first three phases. The GC figures use only the first three recordings, which exclude histogram-triggered collection.

Sixteen more distant selections followed, for 19 measured selections plus warmup. All 1,216 requested measured chunks and 64 warmup chunks passed positive loaded checks, save and forced-ticket cleanup. Actual generation also includes dependency halos, so those counts are not total chunks generated. After clean shutdown, offline inspection found 3,409 full Overworld chunks and confirmed seed `846731092` with `terraforged:generator`.

| Snapshot | Retained CacheValue count | Retained TerrainData count | All live object bytes |
| --- | ---: | ---: | ---: |
| After warmup | 344 | 352 | 351,866,056 |
| After phase 3 | 728 | 736 | 371,451,632 |
| After phase 7 | 1,240 | 1,249 | 401,325,528 |
| After phase 11 | 1,752 | 1,762 | 416,630,880 |
| After phase 15 | 2,033 | 2,153 | 412,075,152 |
| After phase 19 | 2,028 | 2,393 | 423,558,320 |
| After final 15-second idle | 2,028 | 2,393 | 400,162,168 |

Cache entries plateau below 2,048 while additional areas are generated. The slight difference from the maximum is expected with concurrent eviction and explicit removal. This validates the cache-entry bound for this workload. TerrainData objects exceed cache entries after eviction because other consumers can retain them; the final count is 365 greater than the entry count. These measurements therefore do not prove that all terrain-related memory is bounded or identify the remaining holders. A heap dominator analysis is required before attributing those references to a leak rather than loaded chunks or ongoing consumers. Evicted data is deliberately not recycled while such references may remain.

Raw evidence is in `/workspace/scratch/profiles/forge-bounded/`, including `results.json`, `command.txt`, the individual `heap-*.txt` snapshots and `heap-final.txt`, and JFR recordings. The extended recording includes diagnostic histogram collections and must not be combined with the first three recordings for the GC comparison above. Derived `gc-1.json` through `gc-3.json` contain the events used for that table.
