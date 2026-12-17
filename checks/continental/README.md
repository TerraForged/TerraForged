# Manual continuous-continent checks

These standalone checks compile the current production classes against an existing NeoForge development classpath. They are excluded from the build pipeline. Run `buildAll` once before first use and use JDK 21.

```sh
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --check
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --sampler
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --metrics
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/continental/run.sh --benchmark
JAVA_HOME=/workspace/.setup/jdks/java21 ATLAS_SIZE=1536 bash checks/continental/run.sh --atlas /tmp/continental-atlas
```

`--check` exercises 75 production drainage tiles across seeds 846731092, -17359241 and 0. It verifies finite values, strict descending parent potential, 34,200 overlapping-node comparisons including lake levels, negative-coordinate seams, reverse creation order, pressure beyond the 64-entry cache and concurrent access. Parent comparisons exclude the outermost halo where a parent can legitimately lie outside the stored array. Strictly descending height/coordinate potential excludes cycles; local minima may terminate on land. Flow uses a finite 24-step horizon, so this check does not assert global accumulation conservation or that every land node reaches an ocean. Three fixtures invoke the production lake-certification method: enclosed bowl, open radius boundary and lower-root rejection.

`--sampler` compares 102 actual terrain samples, including visible confluences and a certified pool, through fresh/reversed lookup, alternate seeds, cache pressure and concurrent access. It also checks actual certified-pool water above sampled ground. No mock terrain algorithm is used.

`--metrics` samples the actual production terrain generator on the same 256×256 raster over a 100,000-block square centered at world 0,0 for all three seeds. Land includes dry ground and inland water. Four- and eight-neighbor component sizes are coarse raster measurements, not exact connected-world or traversal proofs. The sample spacing is approximately 391 blocks, which can omit narrow isthmuses, channels and islands. No erosion or Minecraft decoration is applied.

`--atlas` renders the same world extent plus a 2,500-block watershed and 512-block confluence crop for each seed. The confluence has at least two incoming flow-8 channels visibly sampled as rivers. Water widths are not inflated. Images include seed, world coordinates, extent and scale bars. Rendered colors depict actual sampled terrain before erosion and decoration.

Standalone sampler setup uses reflection only to assign the exact normal-preset `NoiseLevels(true, 1, 62, 22, 480, 128)` because the regular constructor initializes Minecraft registry-dependent dimension limits outside a running game. The resulting horizontal frequency is approximately 0.46411484. Production generator logic remains unchanged.

The bounded benchmark uses 1,024 actual points covering ocean, land, rivers and pools. After 100,000 warmup samples, three 100,000-sample passes observed 192–271 ms and 624/0/0 caller-thread allocated bytes. A fresh-generator sweep of the points allocated 680,232 bytes, excluding generator construction. Other task work was active; timings are observations, not a full-server or comparative speedup claim. It remains a manual tool.
