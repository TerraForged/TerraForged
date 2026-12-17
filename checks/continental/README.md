# Manual continuous-continent checks

These standalone checks compile the current production classes against an existing NeoForge development classpath. They are excluded from the build pipeline. Run `buildAll` once before first use and use JDK 21.

```sh
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --check
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --sampler
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --metrics
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --benchmark
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --reach
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --geometry /tmp/river-profile.csv
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --transitions
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --crossings
bash checks/continental/run.sh --hydrology
bash checks/continental/run.sh --wetlands
bash checks/continental/run.sh --precision
bash checks/continental/run.sh --plan-benchmark
bash checks/continental/run.sh --chunk-benchmark
JAVA_HOME=/workspace/.setup/jdks/java21 ATLAS_SIZE=1536 bash checks/continental/run.sh --atlas /tmp/continental-atlas
```

`--check` exercises 75 production drainage tiles across seeds 846731092, -17359241 and 0. It verifies finite values, that every reached land node has a strictly lower parent in (level, order), 34,200 overlapping-node comparisons including levels, order, fill and lake levels, negative-coordinate seams, reverse creation order, pressure beyond the 64-entry cache and concurrent access. Four fixtures invoke the production basin method.

`--hydrology` covers 81 tiles per seed. It requires that no land node is unreached, that no node is an unplanned sink, that flow and width never decrease and water level never rises downstream, and it follows every river source to its end, which must be the ocean or an inland sea. It reports lake, fill and incision extremes.

`--wetlands` samples block patches in level marsh cells and requires every pool column to be enclosed: each neighbour is water at no lower a level or ground at least as high.

`--precision` compares the double-precision field with a float reference near the origin and counts repeated elevation steps along a line at increasing distance from it.

`--plan-benchmark` times cold tile planning beside planned tiles and in isolation. `--chunk-benchmark` times whole-chunk noise generation on one thread, with and without erosion, for fresh chunks. Neither measures a running server.

`--sampler` compares 102 actual terrain samples, including visible confluences and a certified pool, through fresh/reversed lookup, alternate seeds, cache pressure and concurrent access. It also checks actual certified-pool water above sampled ground. No mock terrain algorithm is used.

`--metrics` samples the actual production terrain generator on the same 256×256 raster over a 100,000-block square centered at world 0,0 for all three seeds. Land includes dry ground and inland water. Four- and eight-neighbor component sizes are coarse raster measurements, not exact connected-world or traversal proofs. The sample spacing is approximately 391 blocks, which can omit narrow isthmuses, channels and islands. No erosion or Minecraft decoration is applied.

`--atlas` renders the same world extent plus a 2,500-block watershed and 512-block confluence crop for each seed. The confluence has at least two incoming flow-8 channels visibly sampled as rivers. Water widths are not inflated. Images include seed, world coordinates, extent and scale bars. Rendered colors depict actual sampled terrain before erosion and decoration.

Standalone sampler setup uses reflection only to assign the exact normal-preset `NoiseLevels(true, 1, 62, 22, 480, 128)` because the regular constructor initializes Minecraft registry-dependent dimension limits outside a running game. The resulting horizontal frequency is approximately 0.46411484. Production generator logic remains unchanged.

The bounded benchmark uses 1,024 actual points at fixed patches covering ocean, land and rivers, and also reports the continent and river share of a sample alone. At this revision it observed about 160 ms per 100,000 warm samples with no steady allocation, and about 0.58 µs per sample for continent and river work. It remains a manual tool outside builds.

A matched fixed-coordinate crop can be rendered without reselecting a confluence:

```sh
JAVA_HOME=/workspace/.setup/jdks/java21 ATLAS_SIZE=1536 bash checks/continental/run.sh --atlas /tmp/river-crop 846731092 -1034 -6619 512
```

The same coordinates, seed, dimensions and preset scaling must be used on both revisions. Preserve compiled production classes and classpath for baseline runs rather than compiling changed sources under the old revision label.

`--reach` follows production parent links from fixed river origins sampled at eight-grid-point intervals across 25 tiles per seed and reports termination and downstream distances. `--hydrology` is the exhaustive form of this check.

`--geometry` checks production curve projection and longitudinal profiles, counts fall edges over 81 tiles, and walks the 40 steepest falls per seed block by block through the actual sampler, requiring every pair of neighbouring water columns to share a face.

`--crossings` rejects active opposing diagonal edges crossing the same grid cell across 81 tiles per seed. `--transitions` samples the actual generator along channels entering lakes and confluences and across every junction. It asserts no increasing water step, no spread in water level within a junction and no inland non-water gap.

These are bounded three-seed fixtures. The downhill and termination properties follow from the solver's construction; the checks confirm the implementation on the sampled tiles.
