# Manual performance checks

These checks are intentionally excluded from Gradle build/test tasks. No throughput or allocation improvement has yet been measured. Pool and cache fixes address demonstrated correctness defects; disabling unsafe recycling can increase allocations on cache misses.

Use Java 21 and one dedicated server at a time. Use identical heap sizes, processor limits, seed, world preset, mods, view distance and simulation distance for every comparison. Record the commit, loader versions, CPU, memory, JVM command line and server properties alongside results. Test clean disposable worlds, never existing player saves.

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
JAVA_HOME=/path/to/jdk21 bash tools/profile-server.sh SERVER_PID /absolute/path/terraforged.jfr
```

The script prints the JVM command line and starts a bounded recording. It does not drive chunks, stop the server, or alter a world. Stop recording after the workload:

```sh
/path/to/jdk21/bin/jcmd SERVER_PID JFR.stop name=terraforged
/path/to/jdk21/bin/jfr summary /absolute/path/terraforged.jfr
```

Inspect allocation samples by class and stack, GC pause events, thread parking and CPU samples in JDK Mission Control. Prioritize terrain arrays, erosion buffers, cache entries and future/task objects. JFR allocation sampling is approximate: do not present sampled object totals as exact bytes per chunk. Use the same recording configuration for all comparisons. Optional `jcmd SERVER_PID GC.class_histogram` can pause the server and trigger collection; run it only after timing, and label it separately.

## Two-generation cache policy

Terrain futures (2,048 entries), cave contexts (1,024), legacy Engine tiles (256) and rivers (256) now use bounded rotating generations backed by Minecraft’s FastUtil. Each capacity is the combined limit across two equal generations. New entries enter young; old hits promote the stored entry; inserting into a full young generation discards old and rotates the maps. Young hits do not maintain access order, so this is approximate generational LRU. Idle caches retain at most their bound until reuse or collection; no clock or scheduled expiry is involved.

The Engine tile cache previously expired after 60 seconds and the river cache after five minutes. River capacity is now explicit; its former initial map size was not a limit. Expiry timestamps and the scheduler that retained cache instances have been removed. Eviction drops references without recycling objects still held by callers. Existing small, fixed-size lossy noise caches retain their specialized policy. Tile disposal now removes only the matching cached entry, preventing an evicted tile from closing a newer replacement with the same region key.

Critical manual checks cover bounds, rotation, promotion, concurrent creation, failure handling and retained values. Object-key promotion preserves the canonical stored key when lookup uses a mutable reusable key. Run `checks/generations/run.sh` and `checks/libraries/run.sh` with `JAVA_HOME` and `FASTUTIL_JAR` set; neither is attached to the build pipeline.

The measurements below predate this migration and describe the previous size-bounded policy. They do not establish throughput or allocation gains for the two-generation implementation.

## Current ownership constraints

Concurrent caches expose values without leases. Eviction does not establish that readers have finished, and future completion does not establish that dependent consumers have finished. Terrain arrays, river pieces and continent cells therefore cannot safely return to pools on eviction. Any future recycling optimization must first demonstrate exclusive ownership or implement leases, and must be checked under concurrent generation before benchmarking.

## Dependency-free RCON workload

`tools/check-world.py` uses Python's standard library and vanilla commands. Enable RCON on a disposable server and supply its password through `RCON_PASSWORD` (never commit it). Use port 25595 for the prepared NeoForge server and 25596 for Fabric. Run an 8×8 or 16×16 square at distant chunk coordinates; the world must have no existing forced chunks.

```sh
python3 tools/check-world.py --port 25595 --chunk-x 512 --chunk-z 512 --side 8
```

Each chunk requires a positive `execute if loaded` response. The helper has a deadline, saves and flushes after completion, removes its forced chunk selection, and optionally sends `stop` with `--stop`. JSON timing includes submission and polling overhead but excludes authentication, preflight and saving. It measures chunk availability, not isolated generation CPU time; use fresh coordinates/worlds and inspect the recording alongside the result. Do not compare these timings directly with Chunky timings. The optional stop command is sent only after success; check server logs/process exit separately.

## Saved-world inspection

After stopping a disposable server, run `python tools/inspect-world.py /path/to/world --hashes /path/to/hashes.json`. The standard-library reader reports chunk statuses, biome palette occurrences and structure starts in fully generated chunks. Palette occurrences are not biome volume or player population counts. Section hashes cover block states and biomes, excluding light arrays and time fields; comparing common coordinates before and after reload helps detect unintended terrain changes. Normal block updates can legitimately change hashes, so investigate differences rather than assuming corruption. Do not inspect region files while the server is writing them.

For an encoding-independent comparison, run `python tools/compare-worlds.py /path/to/before/region /path/to/after/region`. It decodes blocks and biomes for common full chunks and reports exact transitions. Compare stopped snapshots; it rejects missing inputs and a comparison with no common full chunks.

## Endless worlds: window building (2026-12-21)

An endless world is read through windows of 4096 blocks (`Regions`). A window is put together from the coarse tiles, seams and patches under it, and each new window is simulated on the region thread while chunks there wait. Most of the cost of a new world, and of exploring, is this simulation, not per-chunk work.

How a window is built, and what keeps it fast:

- A window's patches, with the three rings round them that its water and ice are passed in from, read a square of coarse tiles: 4 by 4 at a world size of 8192 (about 13 MB a tile), 3 by 3 at 16384, 2 by 2 at 32768, where a tile is about 150 MB. `Regions` keeps that square, at least six tiles, and four seams to a tile. Six tiles at 8192 made the same window rebuild its own tiles: the first window of a world built 27 coarse tiles for its 16.
- The coarse tiles a window will read are worked out from its patches (`Regions.prefetch`) and the missing ones are simulated side by side, up to eight at once (half the cores). Then the seams are made in the order the patches would ask for them (`Tiles.gather`), and the missing patches are made up to eight at once, reading tiles and seams through a lock (`Regions.patches`). The four calibration tiles are also simulated side by side.
- Every tile, seam and patch is simulated alone from its place, so none depends on which thread made it or in what order. The parallel builds run on a pool of their own (`Tiles.side`), whose threads go after 30 idle seconds, not on the common pool or the game's workers: a worker that waits on the simulation's parallel streams may take up other work of the pool, which could need the very thing it is waiting for.
- Lattice-cell map keys go through `Noise.key`. Packing two coordinates into the halves of a long is not enough: a long's hash folds the halves together, and a concurrent map turns the colliding buckets into trees that are slow to search.
- `InlandSeas` reads the water's field once over each square of cells and puts each block's margin together from those squares. Margins of neighbouring blocks overlap, and the field of the small basins asks the island volcanoes at every cell.

Measured on 24 cores with the Standard preset (as of fa745182, and the earlier Standard (Endless) before it, with the same results), seed 1, while other work ran on the machine. The standalone timing harness builds `Regions` from the simulation sources and fastutil alone and checks a digest of every field of each window's map and of 256 plans; every map came out the same to the bit as before these changes, on seeds 1, 77 and 1939395792, with the windows built in either order. `OverlapCheck` gives the same figures as before.

| Stage | Before | After |
| --- | ---: | ---: |
| Calibration (4 tiles) | 4.2-5.2 s | 2.1-2.3 s |
| First window | 21.5-24.3 s | 3.6 s |
| Next windows | 2.6-8.7 s | 0.9-1.2 s |
| Processor time over five windows | 440 s | 120 s |
| Settings map, whole view, four times zoomed out (100 tiles) | 4.8-5.3 s | 3.7 s |
| World size 16384: calibration, first window | 10.1 s, 9.9 s | 4.2 s, 3.3 s |
| World size 32768: calibration, first window | 32.9 s, 25.9 s | 10.7 s, 7.6 s |

Retained heap after five windows at 8192 is about 320 MB more (475 MB to 797 MB in the harness), the larger tile and seam caches; about 85 MB more at 16384 and the same at 32768.

On a Fabric dedicated server (seed 1, endless, view distance 8, `-Xmx6G`, two runs each), with 16 by 16 chunks force-loaded in turn:

| | Before | After |
| --- | ---: | ---: |
| Server start (Done) | 24.4-25.4 s | 6.8-7.1 s |
| 256 chunks in a new area | 26.0-37.0 s | 8.1-11.1 s |
| 256 chunks beside one just made | 3.8-5.5 s | 3.6-5.4 s |

Once the windows are in memory, chunks come at about 50-70 a second, and the simulation's part of that is small. JFR on the server puts about a third of the chunk workers' time in the game's own surface rules (`SurfaceSystem.buildSurface`, applied to every stone block of a column), and most of the rest in features and light. Reading the chunk's biomes directly in the surface pass gave no measurable gain and was not kept.

## Historical measurements

The [1.20.1 performance record](performance-1.20.1.md) documents the cache leak and verified 2,048-entry bound, with workload timings, JFR and retained-heap measurements. Those measurements are not a 1.21.1 benchmark. The ownership fixes and cache bound are retained in the new port.

## Minecraft 1.21.1 baseline before the cave-cache bound

This current-target run used NeoForge 21.1.268, Java 21, seed `846731092`, view/simulation distance 4, and `-Xms512M -Xmx2G -XX:ActiveProcessorCount=2`. The fresh world was prepared and saved, then the server restarted before warmup; no diagnostic agent was attached to the profiling process. The profiled jar SHA-256 was `5df0f01be1c8dbad6ed1c8f2911903b303105ea13eb466f3c1227eb91ebcd624`. It includes the terrain-cache bound but precedes the cave-cache bound. Different Minecraft, loader and JVM versions make comparison with the earlier 1.20.1 numbers unsuitable as a performance claim.

Warmup and selections followed the same 8×8 RCON protocol. All 19 measured selections (1,216 requested chunks) and 64 warmup chunks passed loading, saving and ticket cleanup. Dependency halos are additional generated chunks.

| Phase | Elapsed seconds | Chunks/second | GC events | Sum of pauses ms | Longest pause ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1 | 9.316 | 6.870 | 5 | 178.261 | 47.644 |
| 2 | 8.269 | 7.740 | 8 | 171.507 | 35.507 |
| 3 | 10.177 | 6.289 | 9 | 277.683 | 57.095 |

Only phase 1–3 JFR events are used for this GC table; diagnostic collections between phases and in the extended recording are excluded.

Thread-allocation counters provide a qualified alternative to allocation-sample weights. Matching the first and last `jdk.ThreadAllocationStatistics` event by Java thread ID gives the following observed sums; threads without both observations are excluded. These counters include the whole server, JFR and command/save overhead across the recording window. They do not identify TerraForged's allocation share, exact workload-only bytes or exact bytes per generated chunk.

| Phase | Threads with paired counters | Counter window seconds | Observed allocated-byte delta |
| --- | ---: | ---: | ---: |
| 1 | 52 | 10.269 | 1,567,783,920 |
| 2 | 52 | 8.763 | 2,380,627,016 |
| 3 | 53 | 10.841 | 3,898,167,552 |

| Snapshot | Terrain cache entries | CarverChunk objects | TerrainData objects | All live object bytes |
| --- | ---: | ---: | ---: | ---: |
| Warmup | 128 | 96 | 146 | 252,281,096 |
| Phase 3 | 512 | 275 | 534 | 406,773,872 |
| Phase 7 | 1,024 | 515 | 1,046 | 495,309,784 |
| Phase 11 | 1,536 | 757 | 1,560 | 492,585,520 |
| Phase 15 | 2,017 | 995 | 2,051 | 465,189,376 |
| Phase 19 | 2,028 | 1,235 | 2,300 | 473,970,640 |
| Final idle | 2,028 | 1,235 | 2,300 | 445,700,800 |

The terrain cache plateaus, but cave contexts continue growing by roughly 60 per area. Source inspection found a separate unbounded `NoiseCaveGenerator.cache`: carving stores a `CarverChunk` with a `TerrainData` reference, and only later decoration removes it. Partial-status dependency halos may never decorate. Additionally, pooled carvers retained their last terrain reference. This establishes another retention path; it does not prove that every TerrainData object outside the main cache belongs to that path.

The followup fix caps the cave cache at 1,024 entries and clears terrain/mask/modifier references on exclusive post-decoration pool return. Eviction does not return objects to the pool. The existing cache-miss reconstruction uses `carve=false`, collecting decoration metadata without changing blocks or biome containers. The followup measurements and partial-status restart check below validate this change within their stated scope.

Raw evidence: `/workspace/scratch/profiles/neoforge-1.21.1-bounded/`. Files include `results.json`, `command.txt`, `heap-*.txt`, `phase-*.jfr`, and derived `metrics-1.json` through `metrics-3.json` containing GC and thread-allocation events. No general throughput improvement is inferred from this single run.

## Minecraft 1.21.1 followup with both cache bounds

The same NeoForge/Java/settings protocol was repeated with artifact SHA-256 `167419393efc8f64e898b2f9f37a0d26ccb2770f5ed5f367cf141a88a3385e37`. A separate fresh world was prepared, saved and restarted before warmup, matching the preceding baseline. No other server JVM or diagnostic agent participated. All 19 measured areas plus warmup passed the RCON checks.

| Phase | Elapsed seconds | Chunks/second | GC events | Sum of pauses ms | Longest pause ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1 | 9.031 | 7.086 | 6 | 169.181 | 40.117 |
| 2 | 8.098 | 7.903 | 8 | 186.763 | 30.356 |
| 3 | 11.450 | 5.589 | 8 | 273.053 | 71.566 |

| Phase | Threads with paired allocation counters | Counter window seconds | Observed allocated-byte delta |
| --- | ---: | ---: | ---: |
| 1 | 53 | 9.582 | 1,343,858,576 |
| 2 | 53 | 8.768 | 2,445,089,912 |
| 3 | 54 | 12.283 | 3,912,174,816 |

The same whole-server counter-window caveats apply. GC and allocation statistics here use only the first three recordings, excluding later diagnostic histogram collections. These single paired runs do not establish a general throughput, pause-time or allocation-rate improvement. Phase 3 was slower in this followup, and cache bounds had not yet been reached during the first three phases.

| Snapshot | Terrain cache entries | CarverChunk objects | TerrainData objects | All live object bytes |
| --- | ---: | ---: | ---: | ---: |
| Warmup | 128 | 95 | 138 | 245,412,904 |
| Phase 3 | 512 | 275 | 530 | 401,254,496 |
| Phase 7 | 1,024 | 515 | 1,044 | 469,205,392 |
| Phase 11 | 1,536 | 755 | 1,556 | 538,441,016 |
| Phase 15 | 2,016 | 993 | 2,049 | 509,158,424 |
| Phase 19 | 2,025 | 1,043 | 2,111 | 605,165,392 |
| Final idle | 2,025 | 1,043 | 2,111 | 572,280,392 |

At the final snapshot, the earlier run retained 1,235 carver contexts versus 1,043 here, and 2,300 terrain objects versus 2,111 here. CarverChunk counts include the pool and in-flight objects, not only cached entries; 1,043 is therefore consistent with a 1,024-entry cache plus the bounded pool. The growth slows as that bound is reached. This supports the intended cache-retention behavior for the tested workload, rather than an exact cap on all live instances.

Whole live heap was higher in the followup despite fewer carver and terrain objects. Chunk unloading, other server state and timing affect that measurement, so neither whole-heap savings nor regressions can be causally assigned to this change from these snapshots. The remaining terrain references are not exhaustively attributed. Partial-status chunk recovery after cache loss is validated separately; this profiling sequence alone does not establish that behavior.

Raw evidence: `/workspace/scratch/profiles/neoforge-1.21.1-carver-bounded/`, with the same results, histograms, recordings and derived `metrics-1.json` through `metrics-3.json` structure as the baseline.

The dominant final-histogram increases were Minecraft palette, section and associated lock objects (about 97 MB), plus about 18 MB of `long[]` arrays whose contents were not attributed. Chunk-holder counts rose from 4,247 to 6,495. This supports differing retained chunk state rather than growth in the bounded TerraForged caches. Fixed wall-clock idle periods do not synchronize Minecraft’s chunk unloading.

## Partial-chunk recovery

After the fixed workload, a clean shutdown confirmed chunks `(252,256)` and `(256,252)` were saved at `minecraft:carvers`. A fresh process then loaded an 8×8 area covering them. All 64 loaded checks passed, and after save/shutdown both chunks were `minecraft:full`. The restart removes the in-memory carver cache and exercises its reconstruction path. This validates recovery after cache loss; it is not a separate forced live-eviction test. Evidence: `/workspace/scratch/carver-resume-before.jsonl`, `carver-resume-after.jsonl` and `carver-resume-loaded.json`.

## Generation optimization pass after rotating caches

The baseline is `fe92b72`, using NeoForge 21.1.268, Java 21, seed `846731092`, a fresh saved/restarted world, two active processors and a 2 GB maximum heap. Runs used an 8×8 warmup and three distant 8×8 measured selections. Histograms ran after timing; only one server or benchmark ran at a time. CPU sampling attributed 1,193 of 2,505 execution samples (47.6%) to `ErosionFilter.applyDrop` as the first TerraForged frame.

The only retained code change corrects `BiomeList.grow` so it does not copy an array whose capacity already equals the requested size. This removes a redundant allocation on reuse. No generation-speed or whole-server GC improvement is established by this pass.

### Rejected experiments

An initial height-only interpolation/brush-lookup rewrite passed 45 exact-float-bit comparisons but was slower in three separately warmed JVMs. Old/new medians were 152.738/158.112 ms, 160.663/163.696 ms and 155.407/158.131 ms per 64 synthetic maps. Each process used 100 warmup rounds, alternating execution order and 11 measured rounds with smooth and noisy inputs. The arithmetic rewrite was reverted.

A broader server candidate shared immutable interior brush weights, copied heightmaps by row, cleared retained neighbor futures, reused river/biome lookup callbacks and fixed biome-list capacity. Alternating baseline/candidate/baseline/candidate runs consistently favored the baseline. A smaller candidate kept only weight sharing and the biome-list fix; it was also slower for this workload. All changes except the biome-list condition were reverted. These grouped experiments do not identify the individual causes of the regressions.

| Run | Phase 1 seconds | Phase 2 seconds | Phase 3 seconds | Total seconds |
| --- | ---: | ---: | ---: | ---: |
| Baseline A1 | 8.730 | 8.238 | 10.425 | 27.392 |
| Broad candidate B1 | 9.649 | 9.286 | 10.189 | 29.123 |
| Baseline A2 | 8.524 | 8.275 | 10.282 | 27.081 |
| Broad candidate B2 | 9.886 | 9.266 | 10.059 | 29.211 |
| Weight sharing + capacity fix C | 9.822 | 9.540 | 9.385 | 28.748 |

Totals use unrounded measurements. B averaged approximately 7.1% slower than A; C was 5–6% slower than the two baselines. The repeated baseline was rebuilt from exact commit `fe92b72` in an isolated archive directory. ZIP timestamps differed, so its artifact was not byte-identical to the unavailable original jar.

The rejected weight-sharing implementation reduced default 48×48 filters from 2,304 distinct weight arrays to 1,248, saving 612,480 float-payload bytes plus 1,056 array headers per filter. Despite this structural memory saving and exact erosion output, its full-server result did not justify retaining it. Erosion arithmetic and brush allocation remain unchanged in the final code.

Manual experimental checks and raw kernel results are preserved locally under `/workspace/scratch/erosion-benchmark/`; they were not added to the build pipeline. Server evidence is under `/workspace/scratch/profiles/neoforge-generations-{baseline,optimized,control,optimized-repeat,sharing}/`.

### Allocation and correctness limits

| Run | GC events | Total pauses ms | Longest pause ms | Paired thread allocation delta GB |
| --- | ---: | ---: | ---: | ---: |
| Baseline A1 | 18 | 548.8 | 55.9 | 8.056 |
| Broad candidate B1 | 30 | 727.4 | 54.1 | 8.595 |
| Baseline A2 | 22 | 702.9 | 73.2 | 9.011 |
| Broad candidate B2 | 24 | 680.8 | 48.2 | 7.751 |
| Weight sharing C | 25 | 675.3 | 58.5 | 8.935 |

GC metrics sum the three timed recordings. Allocation deltas sum JFR thread counters for threads with paired samples; they cover differing recording windows and omit unpaired threads. They are whole-server observations, not exact TerraForged allocation totals or bytes per chunk. Neither the broader nor smaller candidate established a GC benefit.

JFR allocation weights were strongly skewed: the terrain-data site had only 14 events, and the biome callback only two. An individual erosion-array sample carried over 1 GB of weight. These identify sites to inspect, not exact bytes or a trustworthy ranking of allocation volume. Surface-generation allocation also includes vanilla Minecraft work below TerraForged frames. The discarded callback-reuse experiment did not establish a whole-server GC saving.

Independent same-code baseline runs were not byte-for-byte world equivalents: 625 common full chunks included 306 changed chunks, 51 changed biome cells and 89,736 block-cell transitions. Differences included ores, snow and cave decoration. Baseline versus B1 had 287 changed chunks and 35 changed biome cells, so that comparison cannot establish an optimization-caused difference or full-world equivalence. The 45 exact erosion comparisons were the narrower verified invariant for the discarded experiments. Different generated decorations can also change the amount of work, so the server timings do not isolate individual operations or support a universal slowdown claim. They were sufficient to reject the candidates conservatively. Full-world generation-order determinism requires a [separate investigation](generation-determinism.md).
