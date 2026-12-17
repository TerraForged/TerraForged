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
JAVA_HOME=/workspace/.setup/jdks/java21 ATLAS_SIZE=1536 bash checks/continental/run.sh --atlas /tmp/continental-atlas
```

`--check` exercises 75 production drainage tiles across seeds 846731092, -17359241 and 0. It verifies finite values, strict descending filled routing potential, 34,200 overlapping-node comparisons including lake levels, negative-coordinate seams, reverse creation order, pressure beyond the 64-entry cache and concurrent access. Parent comparisons exclude the outermost halo where a parent can legitimately lie outside the stored array. Strictly descending routing-potential/coordinate order excludes cycles; local minima may terminate on land. Flow uses a finite 24-step horizon, so this check does not assert global accumulation conservation or that every land node reaches an ocean. Three fixtures invoke the production lake-certification method: enclosed bowl, open radius boundary and lower-root rejection.

`--sampler` compares 102 actual terrain samples, including visible confluences and a certified pool, through fresh/reversed lookup, alternate seeds, cache pressure and concurrent access. It also checks actual certified-pool water above sampled ground. No mock terrain algorithm is used.

`--metrics` samples the actual production terrain generator on the same 256×256 raster over a 100,000-block square centered at world 0,0 for all three seeds. Land includes dry ground and inland water. Four- and eight-neighbor component sizes are coarse raster measurements, not exact connected-world or traversal proofs. The sample spacing is approximately 391 blocks, which can omit narrow isthmuses, channels and islands. No erosion or Minecraft decoration is applied.

`--atlas` renders the same world extent plus a 2,500-block watershed and 512-block confluence crop for each seed. The confluence has at least two incoming flow-8 channels visibly sampled as rivers. Water widths are not inflated. Images include seed, world coordinates, extent and scale bars. Rendered colors depict actual sampled terrain before erosion and decoration.

Standalone sampler setup uses reflection only to assign the exact normal-preset `NoiseLevels(true, 1, 62, 22, 480, 128)` because the regular constructor initializes Minecraft registry-dependent dimension limits outside a running game. The resulting horizontal frequency is approximately 0.46411484. Production generator logic remains unchanged.

The bounded benchmark uses 1,024 actual points at fixed patches. The frozen baseline covered ocean, land, rivers and pools; revised routing changes that mix to ocean, land and rivers. After 100,000 warmup samples, the final weighted-routing implementation observed 207.500/190.460/184.930 ms and 624/0/0 caller-thread allocated bytes per 100,000-sample pass. The frozen baseline observed 190.261/185.724/185.655 ms. The changed terrain mix prevents a throughput comparison. A fresh-generator 1,024-point sweep increased from 20.466 ms and 680,232 allocated bytes to 139.361 ms and 3,090,120 bytes, excluding generator construction. This measures bounded cold planning across the sampled patches, not the cost of one tile or full chunk generation. It remains a manual tool outside builds.

A matched fixed-coordinate crop can be rendered without reselecting a confluence:

```sh
JAVA_HOME=/workspace/.setup/jdks/java21 ATLAS_SIZE=1536 bash checks/continental/run.sh --atlas /tmp/river-crop 846731092 -1034 -6619 512
```

The same coordinates, seed, dimensions and preset scaling must be used on both revisions. Preserve compiled production classes and classpath for baseline runs rather than compiling changed sources under the old revision label.

`--reach` follows actual production parent links from fixed flow-8 origins sampled at eight-grid-point intervals across 25 tiles per seed. It reports ocean/sink/cap termination and downstream distances, with a 2,048-edge cap and explicit cycle detection. Distances follow grid edges at normal preset scaling and are not rendered curve lengths. This is a bounded regional sample, not a global guarantee.

`--geometry /tmp/profile.csv` checks production curve projection endpoints and monotone longitudinal profiles, counts active waterfall-eligible edges over 81 tiles, and records an actual sampler centerline profile for the largest selected drop. The CSV contains ground height, water height and terrain classification. Curve interpolation used to choose query positions is visualization code; assertions invoke production projection/profile methods. Sampler water gradients do not prove flowing or falling Minecraft block states.

`--crossings` rejects active opposing diagonal edges crossing the same grid cell without a graph junction across 81 tiles for each of three seeds. `--transitions` samples the actual generator along channel curves entering certified pools and confluences. It asserts no increasing water steps and no inland non-water gaps; ocean samples at mouths are classified using the actual continuous field. It is a bounded fixture, not a proof about every possible seed.

Final weighted-routing checks passed all 75 tiles, 34,200 overlaps, 102 sampler cases, 70 transition edges and 11,528 active diagonal edges. Sampled ocean termination increased from 12/28, 8/32 and 6/24 origins to 30/31, 42/45 and 26/30 across the three seeds. The sampling grid is unchanged, but active-origin membership changes with flow. Longest traced ocean routes were approximately 13.64, 14.12 and 9.10 km. These regional samples do not guarantee ocean access for every river.
